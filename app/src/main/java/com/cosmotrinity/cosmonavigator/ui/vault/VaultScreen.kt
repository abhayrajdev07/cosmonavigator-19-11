package com.cosmotrinity.cosmonavigator.ui.vault

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.graphics.BitmapFactory

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.filled.Add

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp

import com.cosmotrinity.cosmonavigator.data.DataStoreManager
import com.cosmotrinity.cosmonavigator.data.upsc.subject.UpscSubjectEntity
import com.cosmotrinity.cosmonavigator.data.upsc.subject.UpscSubjectRepository
import com.cosmotrinity.cosmonavigator.data.vault.VaultResourceEntity
import com.cosmotrinity.cosmonavigator.data.vault.VaultResourceRepository
import com.cosmotrinity.cosmonavigator.data.vault.VaultFileManager

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

private val VaultBlue = Color(0xFF45A9E8)

private val vaultFolders = listOf(
    "Class Notes",
    "Short Notes",
    "PYQs",
    "Test Papers",
    "Self-Made Notes",
    "Reference Material"
)

private data class VaultFolderInfo(
    val name: String,
    val fileCount: Int,
    val latestAddedAt: Long?
)

private data class VaultSearchResult(
    val title: String,
    val location: String,
    val category: String? = null,
    val subject: UpscSubjectEntity? = null,
    val folder: String? = null,
    val resource: VaultResourceEntity? = null
)

@Composable
fun VaultScreen(
    dataStore: DataStoreManager,
    subjectRepository: UpscSubjectRepository,
    resourceRepository: VaultResourceRepository,
    fileManager: VaultFileManager
) {
    val goals by dataStore.goalsFlow.collectAsState(initial = null)
    val targetExamYear = goals?.targetExamYear

    if (targetExamYear == null) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
        return
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val subjects by subjectRepository
        .getSubjectsByYear(targetExamYear)
        .collectAsState(initial = emptyList())

    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var selectedSubject by remember { mutableStateOf<UpscSubjectEntity?>(null) }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf(false) }
    var resourcePendingDelete by remember { mutableStateOf<VaultResourceEntity?>(null) }
    var resourcePendingRename by remember { mutableStateOf<VaultResourceEntity?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    val vaultNamePreferences = remember(context) {
        context.getSharedPreferences("cosmovault_custom_names", android.content.Context.MODE_PRIVATE)
    }
    // Compose-observable names ensure the card refreshes immediately after Save.
    val customFileNames = remember { androidx.compose.runtime.mutableStateMapOf<String, String>() }
    var folderViewMode by remember { mutableStateOf("GRID") }
    var showOnlyNonEmptyFolders by remember { mutableStateOf(false) }

    val categories = remember(subjects) {
        val priority = listOf(
            "GS Paper I",
            "GS Paper II",
            "GS Paper III",
            "GS Paper IV"
        )
        val available = subjects.map { it.category }.distinct()

        priority.filter { it in available } +
                available.filterNot { it in priority }.sorted()
    }

    val categorySubjects = remember(subjects, selectedCategory) {
        subjects.filter { it.category == selectedCategory }
    }

    val resourcesFlow = remember(
        targetExamYear,
        selectedSubject?.id,
        selectedFolder
    ) {
        if (selectedSubject != null && selectedFolder != null) {
            resourceRepository.getResources(
                year = targetExamYear,
                subjectId = selectedSubject!!.id,
                folderName = selectedFolder!!
            )
        } else {
            flowOf(emptyList())
        }
    }

    val folderResources by resourcesFlow.collectAsState(initial = emptyList())

    LaunchedEffect(folderResources, targetExamYear, selectedSubject?.id, selectedFolder) {
        folderResources.forEach { resource ->
            val key = "${targetExamYear}_${resource.subjectId}_${resource.folderName}_${resource.id}"
            val savedName = vaultNamePreferences.getString(key, null)
                ?: vaultNamePreferences.getString(resource.id.toString(), null)
            savedName?.let { customFileNames[key] = it }
        }
    }

    // Global database search for actual saved resources.
    val resourceSearchResults by resourceRepository
        .searchResources(targetExamYear, searchQuery.trim())
        .collectAsState(initial = emptyList())

    // Keep folder counts independent of the current search text.
    val allVaultResources by resourceRepository
        .searchResources(targetExamYear, "")
        .collectAsState(initial = emptyList())

    // File counts and latest-added timestamps for the six resource folders.
    val resourceFolderInfos = remember(allVaultResources, selectedSubject?.id) {
        vaultFolders.map { folderName ->
            val files = allVaultResources.filter {
                it.subjectId == selectedSubject?.id && it.folderName == folderName
            }
            VaultFolderInfo(
                name = folderName,
                fileCount = files.size,
                latestAddedAt = files.maxOfOrNull { maxOf(it.createdAt, it.updatedAt) }
            )
        }
    }
    val visibleResourceFolderInfos = if (showOnlyNonEmptyFolders) {
        resourceFolderInfos.filter { it.fileCount > 0 }
    } else resourceFolderInfos

    val latestFolderResource = folderResources.maxByOrNull { it.updatedAt }

    // Keep files in their normal newest-first order. Manual reordering is intentionally disabled.
    val orderedFolderResources = remember(folderResources) {
        folderResources.sortedByDescending { it.createdAt }
    }

    val vaultListState = androidx.compose.foundation.lazy.rememberLazyListState()

    val isSearching = searchQuery.isNotBlank()

    val searchResults = remember(
        subjects,
        categories,
        searchQuery,
        resourceSearchResults
    ) {
        val query = searchQuery.trim()

        if (query.isBlank()) {
            emptyList()
        } else {
            buildList {
                categories.forEach { category ->
                    if (category.contains(query, ignoreCase = true)) {
                        add(
                            VaultSearchResult(
                                title = category,
                                location = "UPSC $targetExamYear",
                                category = category
                            )
                        )
                    }
                }

                subjects.forEach { subject ->
                    if (subject.subjectName.contains(query, ignoreCase = true)) {
                        add(
                            VaultSearchResult(
                                title = subject.subjectName,
                                location = subject.category,
                                category = subject.category,
                                subject = subject
                            )
                        )
                    }
                }

                resourceSearchResults.forEach { resource ->
                    add(
                        VaultSearchResult(
                            title = resource.title,
                            location = "${resource.category} / ${resource.subjectName} / ${resource.folderName}",
                            category = resource.category,
                            subject = subjects.find { it.id == resource.subjectId },
                            folder = resource.folderName,
                            resource = resource
                        )
                    )
                }
            }.distinctBy {
                "${it.category}_${it.subject?.id}_${it.folder}_${it.resource?.id}_${it.title}"
            }
        }
    }

    // Android multi-document picker. Users can select several files in one operation.
    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        val subject = selectedSubject
        val folder = selectedFolder

        if (uris.isNotEmpty() && subject != null && folder != null) {
            scope.launch {
                importing = true

                var importedCount = 0
                var failedCount = 0
                var unsupportedCount = 0

                try {
                    // Process sequentially to avoid memory spikes and concurrent file-name collisions.
                    uris.forEach { uri ->
                        val fileName = getDisplayFileName(context, uri)

                        if (isUnsupportedMediaFile(context, uri)) {
                            unsupportedCount++
                            return@forEach
                        }

                        try {
                            val imported = fileManager.importFile(
                                uri = uri,
                                targetExamYear = targetExamYear,
                                category = subject.category,
                                subjectId = subject.id,
                                folderName = folder
                            )

                            val resource = VaultResourceEntity(
                                targetExamYear = targetExamYear,
                                subjectId = subject.id,
                                category = subject.category,
                                subjectName = subject.subjectName,
                                folderName = folder,
                                title = imported.title,
                                originalFileName = imported.originalFileName,
                                storedFileName = imported.storedFileName,
                                mimeType = imported.mimeType,
                                relativePath = imported.relativePath,
                                resourceType = "FILE",
                                fileSizeBytes = imported.fileSizeBytes
                            )

                            resourceRepository.insertResource(resource)
                            importedCount++
                        } catch (exception: Exception) {
                            failedCount++
                        }
                    }

                    val summary = buildString {
                        append("Imported $importedCount of ${uris.size} files")
                        if (failedCount > 0) append(" • $failedCount failed")
                        if (unsupportedCount > 0) append(" • $unsupportedCount unsupported")
                    }
                    snackbarHostState.showSnackbar(summary)
                } finally {
                    importing = false
                }
            }
        }
    }

    fun openVaultResource(resource: VaultResourceEntity) {
        try {
            val file = fileManager.getFile(resource.relativePath)
            if (!file.exists()) {
                scope.launch {
                    snackbarHostState.showSnackbar("File not found in Vault storage")
                }
                return
            }

            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val openIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(
                    contentUri,
                    resource.mimeType.ifBlank { "application/octet-stream" }
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(openIntent)
        } catch (exception: ActivityNotFoundException) {
            scope.launch {
                snackbarHostState.showSnackbar("No app found to open this file type")
            }
        } catch (exception: Exception) {
            scope.launch {
                snackbarHostState.showSnackbar(
                    "Unable to open file: ${exception.localizedMessage ?: "Unknown error"}"
                )
            }
        }
    }

    fun shareVaultResource(resource: VaultResourceEntity) {
        try {
            val file = fileManager.getFile(resource.relativePath)
            if (!file.exists()) {
                scope.launch { snackbarHostState.showSnackbar("File not found in Vault storage") }
                return
            }
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = resource.mimeType.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, contentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Share ${resource.originalFileName}"))
        } catch (exception: Exception) {
            scope.launch {
                snackbarHostState.showSnackbar(
                    "Unable to share file: ${exception.localizedMessage ?: "Unknown error"}"
                )
            }
        }
    }

    fun deleteVaultResource(resource: VaultResourceEntity) {
        scope.launch {
            try {
                // Remove the physical file first, then its Room metadata.
                fileManager.deleteFile(resource.relativePath)
                resourceRepository.deleteResource(resource)
                snackbarHostState.showSnackbar("${resource.originalFileName} deleted")
            } catch (exception: Exception) {
                snackbarHostState.showSnackbar(
                    "Delete failed: ${exception.localizedMessage ?: "Unknown error"}"
                )
            } finally {
                resourcePendingDelete = null
            }
        }
    }

    val isInsideVault = selectedCategory != null ||
            selectedSubject != null ||
            selectedFolder != null

    BackHandler(enabled = isInsideVault) {
        when {
            selectedFolder != null -> selectedFolder = null
            selectedSubject != null -> selectedSubject = null
            selectedCategory != null -> selectedCategory = null
        }
        searchQuery = ""
    }

    val pageTitle = when {
        selectedFolder != null -> selectedFolder!!
        selectedSubject != null -> selectedSubject!!.subjectName
        selectedCategory != null -> selectedCategory!!
        else -> "CosmoVault"
    }

    resourcePendingDelete?.let { resource ->
        AlertDialog(
            onDismissRequest = { resourcePendingDelete = null },
            title = { Text("Delete resource?") },
            text = {
                Text("${resource.originalFileName} will be permanently deleted from this Vault.")
            },
            confirmButton = {
                TextButton(
                    onClick = { deleteVaultResource(resource) }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { resourcePendingDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    resourcePendingRename?.let { resource ->
        AlertDialog(
            onDismissRequest = { resourcePendingRename = null },
            title = { Text("Rename file") },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    singleLine = true,
                    label = { Text("File name") },
                    placeholder = { Text("Enter your preferred name") }
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameDraft.trim().isNotEmpty(),
                    onClick = {
                        val customName = renameDraft.trim()
                        val nameKey = "${targetExamYear}_${resource.subjectId}_${resource.folderName}_${resource.id}"
                        vaultNamePreferences.edit()
                            .putString(nameKey, customName)
                            .apply()
                        customFileNames[nameKey] = customName
                        resourcePendingRename = null
                        scope.launch { snackbarHostState.showSnackbar("Display name saved: $customName") }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { resourcePendingRename = null }) { Text("Cancel") }
            }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (selectedFolder != null) {
                FloatingActionButton(
                    onClick = { if (!importing) documentPicker.launch(arrayOf("*/*")) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Import files")
                }
            }
        }
    ) { padding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {

            // HEADER
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isInsideVault) {
                    IconButton(
                        onClick = {
                            when {
                                selectedFolder != null -> selectedFolder = null
                                selectedSubject != null -> selectedSubject = null
                                selectedCategory != null -> selectedCategory = null
                            }
                            searchQuery = ""
                        }
                    ) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pageTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "UPSC $targetExamYear",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Vault storage: ${formatFileSize(allVaultResources.sumOf { it.fileSizeBytes })}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // BREADCRUMB
            if (selectedCategory != null) {
                Row(
                    modifier = Modifier.padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Vault",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.clickable {
                            selectedCategory = null
                            selectedSubject = null
                            selectedFolder = null
                            searchQuery = ""
                        }
                    )

                    Text(
                        text = " / $selectedCategory",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium
                    )

                    if (selectedSubject != null) {
                        Text(
                            text = " / ${selectedSubject!!.subjectName}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // GLOBAL SEARCH
            if (selectedFolder == null) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp)
                        .padding(bottom = 8.dp),
                    placeholder = {
                        Text(
                            text = "Search Vault...",
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Filled.Search, contentDescription = "Search")
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
            }

            when {

                // GLOBAL SEARCH RESULTS
                isSearching -> {
                    Text(
                        text = "${searchResults.size} results found",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    if (searchResults.isEmpty()) {
                        EmptyVaultMessage("No results found for \"$searchQuery\"")
                    } else {
                        LazyColumn(
                            state = vaultListState,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 24.dp)
                        ) {
                            items(
                                items = searchResults,
                                key = {
                                    "${it.category}_${it.subject?.id}_${it.folder}_${it.resource?.id}_${it.title}"
                                }
                            ) { result ->
                                SearchResultTile(result) {
                                    selectedCategory = result.category
                                    selectedSubject = result.subject
                                    selectedFolder = result.folder
                                    searchQuery = ""
                                }
                            }
                        }
                    }
                }

                // RESOURCE CONTENT
                selectedFolder != null -> {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "${folderResources.size} ${if (folderResources.size == 1) "file" else "files"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        latestFolderResource?.let { latest ->
                            Text(
                                text = "Last updated: ${formatVaultDate(latest.updatedAt)} · ${latest.originalFileName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (importing) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (folderResources.isEmpty()) {
                        EmptyVaultMessage(
                            "This folder is empty. Tap the + button to import your first resource."
                        )
                    } else {
                        LazyColumn(
                            state = vaultListState,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 24.dp)
                        ) {
                            items(
                                items = orderedFolderResources,
                                key = { it.id }
                            ) { resource ->
                                val nameKey = "${targetExamYear}_${resource.subjectId}_${resource.folderName}_${resource.id}"
                                val customName = customFileNames[nameKey]
                                    ?: vaultNamePreferences.getString(nameKey, null)
                                ResourceFileTile(
                                    resource = resource,
                                    displayName = customName ?: resource.title.ifBlank { resource.originalFileName },
                                    previewFile = fileManager.getFile(resource.relativePath),
                                    onOpen = { openVaultResource(resource) },
                                    onRename = {
                                        renameDraft = customName ?: resource.title.ifBlank { resource.originalFileName }
                                        resourcePendingRename = resource
                                    },
                                    onShare = { shareVaultResource(resource) },
                                    onDelete = { resourcePendingDelete = resource }
                                )
                            }
                        }
                    }
                }

                // SUBJECT RESOURCE FOLDERS
                selectedSubject != null -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${resourceFolderInfos.count { it.fileCount > 0 }} of ${vaultFolders.size} folders have files",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { showOnlyNonEmptyFolders = !showOnlyNonEmptyFolders }) {
                            Text(if (showOnlyNonEmptyFolders) "Show all" else "Hide empty")
                        }
                    }
                    FolderViewControls(folderViewMode) { folderViewMode = it }
                    if (visibleResourceFolderInfos.isEmpty()) {
                        EmptyVaultMessage("No folders contain files yet.")
                    } else if (folderViewMode == "GRID") {
                        ResourceFolderGrid(visibleResourceFolderInfos) { selectedFolder = it }
                    } else {
                        ResourceFolderList(visibleResourceFolderInfos) { selectedFolder = it }
                    }
                }

                // SUBJECTS INSIDE CATEGORY
                selectedCategory != null -> {
                    if (categorySubjects.isEmpty()) {
                        EmptyVaultMessage("No subjects found")
                    } else {
                        FolderViewControls(folderViewMode) { folderViewMode = it }
                        if (folderViewMode == "GRID") {
                            SubjectGrid(categorySubjects) { selectedSubject = it }
                        } else {
                            SubjectList(categorySubjects) { selectedSubject = it }
                        }
                    }
                }

                // ROOT CATEGORY FOLDERS
                else -> {
                    if (categories.isEmpty()) {
                        EmptyVaultMessage(
                            "No subjects found for UPSC $targetExamYear. Add subjects in Planner first."
                        )
                    } else {
                        FolderViewControls(folderViewMode) { folderViewMode = it }
                        if (folderViewMode == "GRID") {
                            FolderGrid(categories) { selectedCategory = it }
                        } else {
                            FolderList(categories) { selectedCategory = it }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultTile(
    result: VaultSearchResult,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Folder,
                contentDescription = null,
                tint = VaultBlue,
                modifier = Modifier.size(32.dp)
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp)
            ) {
                Text(
                    text = result.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = result.location,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ResourceFileTile(
    resource: VaultResourceEntity,
    displayName: String,
    previewFile: java.io.File,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val isImage = resource.mimeType.startsWith("image/", ignoreCase = true)
    val isPdf = resource.mimeType.equals("application/pdf", ignoreCase = true) ||
            resource.originalFileName.endsWith(".pdf", ignoreCase = true)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(12.dp)
    ) {
        // Two-row, single-column card: file information first, all actions below.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpen)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isImage) {
                    val preview = remember(previewFile.absolutePath) {
                        runCatching {
                            if (previewFile.exists()) BitmapFactory.decodeFile(previewFile.absolutePath)?.asImageBitmap() else null
                        }.getOrNull()
                    }
                    if (preview != null) {
                        androidx.compose.foundation.Image(
                            bitmap = preview,
                            contentDescription = "Image preview",
                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(7.dp)),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Icon(Icons.Filled.Image, contentDescription = "Image file", tint = VaultBlue, modifier = Modifier.size(38.dp))
                    }
                } else {
                    Icon(
                        imageVector = if (isPdf) Icons.Filled.PictureAsPdf else Icons.Filled.InsertDriveFile,
                        contentDescription = if (isPdf) "PDF file" else "Document file",
                        tint = if (isPdf) Color(0xFFE05A5A) else VaultBlue,
                        modifier = Modifier.size(38.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = when {
                                isPdf -> "PDF"
                                isImage -> "IMAGE"
                                else -> resource.mimeType.substringAfter("/", "FILE").uppercase()
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = formatFileSize(resource.fileSizeBytes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onShare, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Share", style = MaterialTheme.typography.labelMedium)
                }
                TextButton(onClick = onRename, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)) {
                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Rename", style = MaterialTheme.typography.labelMedium)
                }
                TextButton(onClick = onDelete, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)) {
                    Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Delete", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

private fun getDisplayFileName(context: android.content.Context, uri: Uri): String {
    var name = "Selected file"
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) name = cursor.getString(index) ?: name
            }
        }
    return name
}

private fun isUnsupportedMediaFile(context: android.content.Context, uri: Uri): Boolean {
    val mimeType = context.contentResolver.getType(uri)?.lowercase().orEmpty()
    if (mimeType.startsWith("audio/") || mimeType.startsWith("video/")) return true

    val fileName = runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIndex >= 0 && cursor.moveToFirst()) cursor.getString(nameIndex) else null
        }
    }.getOrNull().orEmpty()

    val extension = fileName.substringAfterLast('.', "").lowercase()
    val unsupportedExtensions = setOf(
        "mp3", "wav", "m4a", "aac", "flac", "ogg", "opus", "wma", "aiff", "mid", "midi",
        "mp4", "mkv", "mov", "avi", "webm", "3gp", "mpeg", "mpg", "m4v", "wmv", "flv"
    )
    return extension in unsupportedExtensions
}

private fun formatFileSize(bytes: Long): String {
    return when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> String.format(
            java.util.Locale.getDefault(),
            "%.2f MB",
            bytes / (1024.0 * 1024.0)
        )
    }
}

@Composable
private fun FolderViewControls(
    viewMode: String,
    onViewModeChange: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = { onViewModeChange("GRID") }) {
            Icon(Icons.Filled.ViewModule, contentDescription = "Grid view", tint = if (viewMode == "GRID") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = { onViewModeChange("LIST") }) {
            Icon(Icons.Filled.ViewList, contentDescription = "List view", tint = if (viewMode == "LIST") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun FolderGrid(folders: List<String>, onFolderClick: (String) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        gridItems(folders) { folder -> FolderTile(folder) { onFolderClick(folder) } }
    }
}

@Composable
private fun ResourceFolderGrid(folders: List<VaultFolderInfo>, onFolderClick: (String) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        gridItems(items = folders, key = { it.name }) { folder ->
            Column(
                modifier = Modifier.fillMaxWidth().clickable { onFolderClick(folder.name) }
                    .heightIn(min = 116.dp).padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box {
                    Icon(Icons.Filled.Folder, contentDescription = null,
                        tint = if (folder.fileCount > 0) VaultBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp))
                    if (folder.fileCount > 0) {
                        Box(Modifier.align(Alignment.TopEnd).size(11.dp).clip(RoundedCornerShape(50)).background(Color(0xFF22C55E)))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(folder.name, style = MaterialTheme.typography.labelMedium, fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                Text("${folder.fileCount} files", style = MaterialTheme.typography.labelSmall,
                    color = if (folder.fileCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ResourceFolderList(folders: List<VaultFolderInfo>, onFolderClick: (String) -> Unit) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(bottom = 96.dp)) {
        items(folders, key = { it.name }) { folder ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onFolderClick(folder.name) }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    Icon(Icons.Filled.Folder, contentDescription = null,
                        tint = if (folder.fileCount > 0) VaultBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(34.dp))
                    if (folder.fileCount > 0) {
                        Box(Modifier.align(Alignment.TopEnd).size(9.dp).clip(RoundedCornerShape(50)).background(Color(0xFF22C55E)))
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(folder.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                    folder.latestAddedAt?.let {
                        Text("Last updated ${formatVaultDate(it)}", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text("${folder.fileCount}", style = MaterialTheme.typography.labelMedium,
                    color = if (folder.fileCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun formatVaultDate(timestamp: Long): String {
    return java.text.SimpleDateFormat("dd MMM yyyy, hh:mm a", java.util.Locale.getDefault())
        .format(java.util.Date(timestamp))
}

@Composable
private fun SubjectGrid(subjects: List<UpscSubjectEntity>, onSubjectClick: (UpscSubjectEntity) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        gridItems(items = subjects, key = { it.id }) { subject -> FolderTile(subject.subjectName) { onSubjectClick(subject) } }
    }
}

@Composable
private fun FolderList(folders: List<String>, onFolderClick: (String) -> Unit) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        items(folders) { folder -> FolderListTile(folder) { onFolderClick(folder) } }
    }
}

@Composable
private fun SubjectList(subjects: List<UpscSubjectEntity>, onSubjectClick: (UpscSubjectEntity) -> Unit) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        items(subjects, key = { it.id }) { subject -> FolderListTile(subject.subjectName) { onSubjectClick(subject) } }
    }
}

@Composable
private fun FolderListTile(name: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Folder, contentDescription = "Folder", tint = VaultBlue, modifier = Modifier.size(34.dp))
        Spacer(Modifier.width(14.dp))
        Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun FolderTile(name: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 104.dp).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Filled.Folder, contentDescription = "Folder", tint = VaultBlue, modifier = Modifier.size(54.dp))
        Spacer(Modifier.height(7.dp))
        Text(name, style = MaterialTheme.typography.labelMedium, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp)
    }
}

@Composable
private fun EmptyVaultMessage(message: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
