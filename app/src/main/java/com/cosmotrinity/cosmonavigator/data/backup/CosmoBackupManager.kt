
package com.cosmotrinity.cosmonavigator.data.backup

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.room.withTransaction
import com.cosmotrinity.cosmonavigator.data.CosmoDatabase
import com.cosmotrinity.cosmonavigator.data.DataStoreManager
import com.cosmotrinity.cosmonavigator.data.StoredAspirantProfile
import com.cosmotrinity.cosmonavigator.data.StoredAspirantGoals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class CosmoBackupManager(
    private val context: Context,
    private val database: CosmoDatabase,
    private val dataStore: DataStoreManager
) {

    private val contentResolver = context.contentResolver

    companion object {
        private const val MAX_BACKUP_SIZE = 100 * 1024 * 1024
        private const val PROFILE_IMAGE_DIRECTORY = "profile_images"
        private const val TIMETABLE_BACKUP_VERSION = 3
        private const val SLEEP_BACKUP_VERSION = 4
        private const val SUNDAY_TIMETABLE_BACKUP_VERSION = 5
        private const val TEST_PERFORMANCE_BACKUP_VERSION = 6
        private const val VAULT_METADATA_BACKUP_VERSION = 7
    }

    // ---------------------------------------------------------
    // EXPORT BACKUP
    // ---------------------------------------------------------

    suspend fun exportBackup(
        destination: Uri,
        password: CharArray,
        selectedCategories: Set<CosmoBackupCategory> = CosmoBackupCategory.entries.toSet()
    ) = withContext(Dispatchers.IO) {

        if (selectedCategories.isEmpty()) throw IOException("Select at least one backup category.")
        val profile = dataStore.profileFlow.first()
        val goals = dataStore.goalsFlow.first()
        val onboardingCompleted =
            dataStore.onboardingCompletedFlow.first()

        // UPSC DATA
        val subjects =
            database.upscSubjectDao().getAllSubjectsForBackup()

        val lectures =
            database.upscLectureDao().getAllLecturesForBackup()

        // CALENDAR DATA
        val historyDao = database.dailyHistoryDao()

        val dailyHistory = historyDao.getAllHistory()

        val dailyHistoryActivities = dailyHistory.flatMap { history ->
            historyDao.getActivitiesForHistory(history.id)
        }

        // TIMETABLE DATA
        val timetableDao = database.dailyTimetableDao()

        val dailyTimetableSettings = timetableDao.getSettings()

        val dailyTimetableActivities =
            timetableDao.getAllActivities()

        val dailyTimetableCompletions =
            timetableDao.getAllCompletions()

        val dailyStudySessions =
            timetableDao.getAllSessions()

        val sundayTimetableActivities =
            database.sundayTimetableDao().getAllActivities()
        val testPerformanceRecords = database.testPerformanceDao().getAllForBackup()

        // DAILY SLEEP DATA
        val sleepDao = database.dailySleepRecordDao()

        val dailySleepRecords =
            sleepDao.getAllRecordsForBackup()

        // COSMOVault structure and metadata only. Never read or copy file bytes.
        val vaultDao = database.vaultResourceDao()
        val vaultResources = vaultDao.getAllForBackup().map { resource ->
            resource.copy(relativePath = "")
        }

        // Test Performance records are text/data only in backups.
        // Attachment URIs point to device-local files and are intentionally cleared.
        val portableTestPerformanceRecords = testPerformanceRecords.map { record ->
            record.copy(attachmentUris = "")
        }

        // The aspirant profile photo is the only binary file included in backup.
        // It is stored inside the encrypted JSON payload; all other file contents remain excluded.
        val profileImageBase64 = profile.profileImageUri
            ?.takeIf { CosmoBackupCategory.PROFILE in selectedCategories }
            ?.let { imageUri ->
                val imageBytes = readProfileImage(Uri.parse(imageUri))
                try {
                    Base64.encodeToString(imageBytes, Base64.NO_WRAP)
                } finally {
                    imageBytes.fill(0)
                }
            }

        // COMPLETE BACKUP DATA
        val backup = CosmoBackupData(
            profile = (profile.takeIf { CosmoBackupCategory.PROFILE in selectedCategories } ?: StoredAspirantProfile()).copy(profileImageUri = null),
            goals = goals.takeIf { CosmoBackupCategory.PROFILE in selectedCategories } ?: StoredAspirantGoals(),
            onboardingCompleted = onboardingCompleted && CosmoBackupCategory.PROFILE in selectedCategories,
            profileImageBase64 = profileImageBase64.takeIf { CosmoBackupCategory.PROFILE in selectedCategories },

            subjects = subjects.takeIf { CosmoBackupCategory.UPSC in selectedCategories }.orEmpty(),
            lectures = lectures.takeIf { CosmoBackupCategory.UPSC in selectedCategories }.orEmpty(),

            dailyHistory = dailyHistory.takeIf { CosmoBackupCategory.CALENDAR in selectedCategories }.orEmpty(),
            dailyHistoryActivities = dailyHistoryActivities.takeIf { CosmoBackupCategory.CALENDAR in selectedCategories }.orEmpty(),

            dailyTimetableSettings = dailyTimetableSettings.takeIf { CosmoBackupCategory.TIMETABLE in selectedCategories },
            dailyTimetableActivities = dailyTimetableActivities.takeIf { CosmoBackupCategory.TIMETABLE in selectedCategories }.orEmpty(),
            dailyTimetableCompletions = dailyTimetableCompletions.takeIf { CosmoBackupCategory.TIMETABLE in selectedCategories }.orEmpty(),
            dailyStudySessions = dailyStudySessions.takeIf { CosmoBackupCategory.TIMETABLE in selectedCategories }.orEmpty(),

            dailySleepRecords = dailySleepRecords.takeIf { CosmoBackupCategory.SLEEP in selectedCategories }.orEmpty(),
            sundayTimetableActivities = sundayTimetableActivities.takeIf { CosmoBackupCategory.TIMETABLE in selectedCategories }.orEmpty(),
            testPerformanceRecords = portableTestPerformanceRecords.takeIf { CosmoBackupCategory.TEST_PERFORMANCE in selectedCategories }.orEmpty(),
            vaultResources = vaultResources.takeIf { CosmoBackupCategory.COSMOVault in selectedCategories }.orEmpty(),
            fileEntries = emptyList(),
            includedCategories = selectedCategories.map { it.name }
        )

        val plainBytes = CosmoBackupJson.encode(backup)

        try {
            val encryptedBytes = CosmoBackupCrypto.encrypt(
                plainData = plainBytes,
                password = password
            )

            try {
                if (encryptedBytes.size > MAX_BACKUP_SIZE) {
                    throw IOException("Encrypted backup is too large.")
                }

                contentResolver.openOutputStream(destination, "w")?.use {
                    it.write(encryptedBytes)
                    it.flush()
                } ?: throw IOException(
                    "Unable to create the backup file."
                )

            } finally {
                encryptedBytes.fill(0)
            }

        } finally {
            plainBytes.fill(0)
        }
    }

    // ---------------------------------------------------------
    // RESTORE BACKUP
    // ---------------------------------------------------------

    suspend fun restoreBackup(
        source: Uri,
        password: CharArray,
        selectedCategories: Set<CosmoBackupCategory> = CosmoBackupCategory.entries.toSet()
    ) = withContext(Dispatchers.IO) {

        // READ ENCRYPTED FILE
        val encryptedBytes = contentResolver
            .openInputStream(source)
            ?.use { input ->
                val bytes = input.readBytes()

                if (bytes.size > MAX_BACKUP_SIZE + 1024) {
                    bytes.fill(0)
                    throw IOException("Backup file is too large.")
                }

                bytes
            } ?: throw IOException(
            "Unable to open the selected backup file."
        )

        // DECRYPT
        val plainBytes = try {
            CosmoBackupCrypto.decrypt(
                encryptedBackup = encryptedBytes,
                password = password
            )
        } finally {
            encryptedBytes.fill(0)
        }

        // DECODE AND VALIDATE
        val backup = try {
            CosmoBackupJson.decode(plainBytes)
        } finally {
            plainBytes.fill(0)
        }

        val restoreCategories = selectedCategories.intersect(
            backup.includedCategories.mapNotNull { name -> CosmoBackupCategory.entries.firstOrNull { it.name == name } }.toSet()
        )
        if (restoreCategories.isEmpty()) throw IOException("Select at least one category that exists in this backup.")
        val selectedBackup = backup.copy(
            profileImageBase64 = backup.profileImageBase64.takeIf { CosmoBackupCategory.PROFILE in restoreCategories },
            subjects = backup.subjects.takeIf { CosmoBackupCategory.UPSC in restoreCategories }.orEmpty(),
            lectures = backup.lectures.takeIf { CosmoBackupCategory.UPSC in restoreCategories }.orEmpty(),
            dailyHistory = backup.dailyHistory.takeIf { CosmoBackupCategory.CALENDAR in restoreCategories }.orEmpty(),
            dailyHistoryActivities = backup.dailyHistoryActivities.takeIf { CosmoBackupCategory.CALENDAR in restoreCategories }.orEmpty(),
            dailyTimetableSettings = backup.dailyTimetableSettings.takeIf { CosmoBackupCategory.TIMETABLE in restoreCategories },
            dailyTimetableActivities = backup.dailyTimetableActivities.takeIf { CosmoBackupCategory.TIMETABLE in restoreCategories }.orEmpty(),
            dailyTimetableCompletions = backup.dailyTimetableCompletions.takeIf { CosmoBackupCategory.TIMETABLE in restoreCategories }.orEmpty(),
            dailyStudySessions = backup.dailyStudySessions.takeIf { CosmoBackupCategory.TIMETABLE in restoreCategories }.orEmpty(),
            sundayTimetableActivities = backup.sundayTimetableActivities.takeIf { CosmoBackupCategory.TIMETABLE in restoreCategories }.orEmpty(),
            dailySleepRecords = backup.dailySleepRecords.takeIf { CosmoBackupCategory.SLEEP in restoreCategories }.orEmpty(),
            testPerformanceRecords = backup.testPerformanceRecords.takeIf { CosmoBackupCategory.TEST_PERFORMANCE in restoreCategories }.orEmpty(),
            vaultResources = backup.vaultResources.takeIf { CosmoBackupCategory.COSMOVault in restoreCategories }.orEmpty(),
            fileEntries = emptyList()
        )

        // Restore the profile photo from the encrypted JSON payload.
        val restoredImageUri = selectedBackup.profileImageBase64?.let { saveProfileImage(it) }

        // Restore Vault structure only; file paths are blank because files are not portable.
        val restoredVaultResources = selectedBackup.vaultResources.map { resource ->
            resource.copy(relativePath = "")
        }
        val restoredTestRecords = selectedBackup.testPerformanceRecords.map { record ->
            record.copy(attachmentUris = "")
        }
        val restoredProfile = selectedBackup.profile.copy(profileImageUri = restoredImageUri)

        // Older backups do not contain timetable information.
        val shouldRestoreTimetable =
            backup.formatVersion >= TIMETABLE_BACKUP_VERSION && CosmoBackupCategory.TIMETABLE in restoreCategories

        // Older backups do not contain sleep records.
        // Preserve existing sleep records when restoring them.
        val shouldRestoreSleepRecords =
            backup.formatVersion >= SLEEP_BACKUP_VERSION && CosmoBackupCategory.SLEEP in restoreCategories

        // Older backups do not contain Sunday timetable activities.
        // Preserve existing Sunday activities when importing them.
        val shouldRestoreSundayTimetable =
            backup.formatVersion >= SUNDAY_TIMETABLE_BACKUP_VERSION && CosmoBackupCategory.TIMETABLE in restoreCategories

        val shouldRestoreTestPerformance = backup.formatVersion >= TEST_PERFORMANCE_BACKUP_VERSION && CosmoBackupCategory.TEST_PERFORMANCE in restoreCategories
        val shouldRestoreVaultMetadata =
            backup.formatVersion >= VAULT_METADATA_BACKUP_VERSION &&
                CosmoBackupCategory.COSMOVault in restoreCategories

        // -----------------------------------------------------
        // SAVE CURRENT DATA FOR ROLLBACK
        // -----------------------------------------------------

        val oldProfile = dataStore.profileFlow.first()
        val oldGoals = dataStore.goalsFlow.first()

        val oldOnboardingCompleted =
            dataStore.onboardingCompletedFlow.first()

        val subjectDao = database.upscSubjectDao()
        val lectureDao = database.upscLectureDao()
        val historyDao = database.dailyHistoryDao()
        val timetableDao = database.dailyTimetableDao()
        val sleepDao = database.dailySleepRecordDao()
        val sundayTimetableDao = database.sundayTimetableDao()
        val testPerformanceDao = database.testPerformanceDao()
        val vaultDao = database.vaultResourceDao()

        val oldVaultResources = vaultDao.getAllForBackup()
        val oldTestPerformanceRecords = if (shouldRestoreTestPerformance) testPerformanceDao.getAllForBackup() else emptyList()
        val oldSubjects = subjectDao.getAllSubjectsForBackup()
        val oldLectures = lectureDao.getAllLecturesForBackup()

        // Calendar rollback data
        val oldDailyHistory = historyDao.getAllHistory()

        val oldDailyHistoryActivities =
            oldDailyHistory.flatMap { history ->
                historyDao.getActivitiesForHistory(history.id)
            }

        // Timetable rollback data
        val oldTimetableSettings = timetableDao.getSettings()
        val oldTimetableActivities = timetableDao.getAllActivities()
        val oldTimetableCompletions = timetableDao.getAllCompletions()
        val oldStudySessions = timetableDao.getAllSessions()
        val oldSundayTimetableActivities =
            if (shouldRestoreSundayTimetable) sundayTimetableDao.getAllActivities() else emptyList()

        // Sleep rollback data
        val oldSleepRecords =
            if (shouldRestoreSleepRecords) {
                sleepDao.getAllRecordsForBackup()
            } else {
                emptyList()
            }

        try {

            // -------------------------------------------------
            // RESTORE ROOM DATABASE
            // -------------------------------------------------

            database.withTransaction {

                // UPSC: DELETE OLD DATA
                if (CosmoBackupCategory.UPSC in restoreCategories) {
                    lectureDao.deleteAllLecturesForRestore()
                    subjectDao.deleteAllSubjectsForRestore()
                }

                // CALENDAR: DELETE OLD HISTORY
                if (CosmoBackupCategory.CALENDAR in restoreCategories) historyDao.deleteAllHistory()

                // TIMETABLE: DELETE OLD DATA
                if (shouldRestoreTimetable) {

                    // Delete dependent records first.
                    timetableDao.deleteAllSessions()
                    timetableDao.deleteAllCompletions()

                    // Then recurring activities.
                    timetableDao.deleteAllActivities()

                    // Remove previous settings.
                    timetableDao.deleteSettings()
                }

                // SUNDAY TIMETABLE: DELETE OLD DATA
                if (shouldRestoreSundayTimetable) {
                    sundayTimetableDao.deleteAllActivities()
                }

                if (shouldRestoreTestPerformance) testPerformanceDao.deleteAll()
                if (shouldRestoreVaultMetadata) vaultDao.deleteAllForBackup()

                // SLEEP: DELETE OLD DATA
                if (shouldRestoreSleepRecords) {
                    sleepDao.deleteAllRecordsForRestore()
                }

                // ---------------------------------------------
                // RESTORE UPSC DATA
                // ---------------------------------------------

                if (CosmoBackupCategory.UPSC in restoreCategories && selectedBackup.subjects.isNotEmpty()) {
                    subjectDao.insertSubjectsForRestore(
                        selectedBackup.subjects
                    )
                }

                if (CosmoBackupCategory.UPSC in restoreCategories && selectedBackup.lectures.isNotEmpty()) {
                    lectureDao.insertLecturesForRestore(
                        selectedBackup.lectures
                    )
                }

                // ---------------------------------------------
                // RESTORE CALENDAR DATA
                // ---------------------------------------------

                // Preserve original history IDs.
                if (CosmoBackupCategory.CALENDAR in restoreCategories) selectedBackup.dailyHistory.forEach { history ->
                    historyDao.insertHistory(history)
                }

                if (CosmoBackupCategory.CALENDAR in restoreCategories && selectedBackup.dailyHistoryActivities.isNotEmpty()) {
                    historyDao.insertHistoryActivities(
                        selectedBackup.dailyHistoryActivities
                    )
                }

                // ---------------------------------------------
                // RESTORE TIMETABLE DATA
                // ---------------------------------------------

                if (shouldRestoreTimetable) {

                    // Restore timetable settings.
                    selectedBackup.dailyTimetableSettings?.let {
                        timetableDao.saveSettings(it)
                    }

                    // Restore recurring activities first.
                    // Explicit IDs preserve completion/session links.
                    if (selectedBackup.dailyTimetableActivities.isNotEmpty()) {
                        timetableDao.insertActivities(
                            selectedBackup.dailyTimetableActivities
                        )
                    }

                    // Restore completion records.
                    if (selectedBackup.dailyTimetableCompletions.isNotEmpty()) {
                        timetableDao.saveCompletions(
                            selectedBackup.dailyTimetableCompletions
                        )
                    }

                    // Restore actual study sessions.
                    if (selectedBackup.dailyStudySessions.isNotEmpty()) {
                        timetableDao.insertSessions(
                            selectedBackup.dailyStudySessions
                        )
                    }
                }

                // ---------------------------------------------
                // RESTORE SUNDAY TIMETABLE
                // ---------------------------------------------

                if (shouldRestoreSundayTimetable && selectedBackup.sundayTimetableActivities.isNotEmpty()) {
                    sundayTimetableDao.insertActivities(selectedBackup.sundayTimetableActivities)
                }

                if (shouldRestoreTestPerformance && restoredTestRecords.isNotEmpty()) {
                    testPerformanceDao.insertAll(restoredTestRecords)
                }

                if (shouldRestoreVaultMetadata && restoredVaultResources.isNotEmpty()) {
                    vaultDao.insertAllForBackup(restoredVaultResources)
                }

                // ---------------------------------------------
                // RESTORE DAILY SLEEP RECORDS
                // ---------------------------------------------

                if (
                    shouldRestoreSleepRecords &&
                    selectedBackup.dailySleepRecords.isNotEmpty()
                ) {
                    sleepDao.insertRecordsForRestore(
                        selectedBackup.dailySleepRecords
                    )
                }
            }

            // -------------------------------------------------
            // RESTORE DATASTORE
            // -------------------------------------------------

            if (CosmoBackupCategory.PROFILE in restoreCategories) {
                dataStore.saveProfile(restoredProfile)
                dataStore.saveGoals(selectedBackup.goals)
                dataStore.setOnboardingCompleted(selectedBackup.onboardingCompleted)
            }

        } catch (error: Exception) {

            // -------------------------------------------------
            // ROLLBACK DATABASE AND DATASTORE
            // -------------------------------------------------

            try {

                database.withTransaction {

                    // Remove partially restored UPSC data.
                    lectureDao.deleteAllLecturesForRestore()
                    subjectDao.deleteAllSubjectsForRestore()

                    // Remove partially restored Calendar data.
                    historyDao.deleteAllHistory()

                    // Restore previous UPSC data.
                    if (oldSubjects.isNotEmpty()) {
                        subjectDao.insertSubjectsForRestore(
                            oldSubjects
                        )
                    }

                    if (oldLectures.isNotEmpty()) {
                        lectureDao.insertLecturesForRestore(
                            oldLectures
                        )
                    }

                    if (shouldRestoreTestPerformance) {
                        testPerformanceDao.deleteAll()
                        if (oldTestPerformanceRecords.isNotEmpty()) testPerformanceDao.insertAll(oldTestPerformanceRecords)
                    }
                        if (shouldRestoreVaultMetadata) {
                        vaultDao.deleteAllForBackup()
                        if (oldVaultResources.isNotEmpty()) vaultDao.insertAllForBackup(oldVaultResources)
                    }

                    // Restore previous Calendar data.
                    oldDailyHistory.forEach { history ->
                        historyDao.insertHistory(history)
                    }

                    if (oldDailyHistoryActivities.isNotEmpty()) {
                        historyDao.insertHistoryActivities(
                            oldDailyHistoryActivities
                        )
                    }

                    // Restore previous timetable only if this
                    // operation was allowed to modify it.
                    if (shouldRestoreTimetable) {

                        timetableDao.deleteAllSessions()
                        timetableDao.deleteAllCompletions()
                        timetableDao.deleteAllActivities()
                        timetableDao.deleteSettings()

                        oldTimetableSettings?.let {
                            timetableDao.saveSettings(it)
                        }

                        if (oldTimetableActivities.isNotEmpty()) {
                            timetableDao.insertActivities(
                                oldTimetableActivities
                            )
                        }

                        if (oldTimetableCompletions.isNotEmpty()) {
                            timetableDao.saveCompletions(
                                oldTimetableCompletions
                            )
                        }

                        if (oldStudySessions.isNotEmpty()) {
                            timetableDao.insertSessions(
                                oldStudySessions
                            )
                        }
                    }

                    // Restore previous Sunday timetable activities.
                    if (shouldRestoreSundayTimetable) {
                        sundayTimetableDao.deleteAllActivities()
                        if (oldSundayTimetableActivities.isNotEmpty()) {
                            sundayTimetableDao.insertActivities(oldSundayTimetableActivities)
                        }
                    }

                    // Restore previous sleep records.
                    if (shouldRestoreSleepRecords) {

                        sleepDao.deleteAllRecordsForRestore()

                        if (oldSleepRecords.isNotEmpty()) {
                            sleepDao.insertRecordsForRestore(
                                oldSleepRecords
                            )
                        }
                    }
                }

                // Restore previous DataStore values.
                if (CosmoBackupCategory.PROFILE in restoreCategories) {
                    dataStore.saveProfile(oldProfile)
                    dataStore.saveGoals(oldGoals)
                    dataStore.setOnboardingCompleted(oldOnboardingCompleted)
                }

            } catch (rollbackError: Exception) {
                error.addSuppressed(rollbackError)
            }

            throw IOException(
                "Backup restoration failed. Existing data was preserved where possible.",
                error
            )
        }
    }


    // ---------------------------------------------------------
    // READ PROFILE PHOTO (the only binary file included in backups)
    // ---------------------------------------------------------
    private fun readProfileImage(uri: Uri): ByteArray {
        val bytes = if (uri.scheme == "file") {
            val file = File(requireNotNull(uri.path) { "Invalid profile image path." })
            file.readBytes()
        } else {
            contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IOException("Unable to read the profile image.")
        }
        if (bytes.isEmpty() || bytes.size > 15 * 1024 * 1024) {
            bytes.fill(0)
            throw IOException("Profile image is empty or larger than 15 MB.")
        }
        return bytes
    }

    // ---------------------------------------------------------
    // SAVE RESTORED PROFILE PHOTO IN APP-PRIVATE STORAGE
    // ---------------------------------------------------------
    private fun saveProfileImage(base64: String): String {
        val imageBytes = try {
            Base64.decode(base64, Base64.DEFAULT)
        } catch (error: IllegalArgumentException) {
            throw IOException("Profile image in backup is invalid.", error)
        }
        if (imageBytes.isEmpty() || imageBytes.size > 15 * 1024 * 1024) {
            imageBytes.fill(0)
            throw IOException("Invalid profile image size.")
        }
        val directory = File(context.filesDir, PROFILE_IMAGE_DIRECTORY)
        if (!directory.exists() && !directory.mkdirs()) {
            imageBytes.fill(0)
            throw IOException("Unable to create profile image storage.")
        }
        val imageFile = File(directory, "profile_${UUID.randomUUID()}.jpg")
        try {
            FileOutputStream(imageFile).use { output ->
                output.write(imageBytes)
                output.flush()
            }
            return Uri.fromFile(imageFile).toString()
        } catch (error: Exception) {
            imageFile.delete()
            throw IOException("Unable to restore profile image.", error)
        } finally {
            imageBytes.fill(0)
        }
    }

}
