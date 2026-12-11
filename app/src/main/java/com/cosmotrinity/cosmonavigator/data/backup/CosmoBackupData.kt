
package com.cosmotrinity.cosmonavigator.data.backup

import com.cosmotrinity.cosmonavigator.data.StoredAspirantProfile
import com.cosmotrinity.cosmonavigator.data.StoredAspirantGoals
import com.cosmotrinity.cosmonavigator.data.upsc.subject.UpscSubjectEntity
import com.cosmotrinity.cosmonavigator.data.upsc.lecture.UpscLectureEntity
import com.cosmotrinity.cosmonavigator.data.dailyhistory.DailyHistoryEntity
import com.cosmotrinity.cosmonavigator.data.dailyhistory.DailyHistoryActivityEntity
import com.cosmotrinity.cosmonavigator.data.timetable.DailyTimetableSettingsEntity
import com.cosmotrinity.cosmonavigator.data.timetable.DailyTimetableEntity
import com.cosmotrinity.cosmonavigator.data.timetable.DailyTimetableCompletionEntity
import com.cosmotrinity.cosmonavigator.data.timetable.DailyStudySessionEntity
import com.cosmotrinity.cosmonavigator.data.sleep.DailySleepRecordEntity
import com.cosmotrinity.cosmonavigator.data.sundaytimetable.SundayTimetableEntity
import com.cosmotrinity.cosmonavigator.data.testperformance.TestPerformanceEntity
import com.cosmotrinity.cosmonavigator.data.vault.VaultResourceEntity

/**
 * Complete data structure for CosmoNavigator encrypted backup.
 *
 * Includes:
 * - Aspirant profile and profile image
 * - UPSC preparation goals
 * - Onboarding completion state
 * - UPSC subjects and lectures
 * - Calendar daily history
 * - Calendar activity snapshots
 * - Daily timetable settings
 * - Recurring timetable activities
 * - Daily activity completion records
 * - Actual study sessions
 * - Daily sleep records
 */
enum class CosmoBackupCategory(val title: String) {
    PROFILE("Profile & Goals"),
    UPSC("UPSC Subjects & Lectures"),
    CALENDAR("Calendar & Study History"),
    TIMETABLE("Daily & Sunday Timetables"),
    SLEEP("Sleep Records"),
    TEST_PERFORMANCE("Test Performance"),
    COSMOVault("CosmoVault Structure & Metadata")
}

data class CosmoBackupData(

    val formatVersion: Int = CURRENT_FORMAT_VERSION,

    val exportedAt: Long = System.currentTimeMillis(),

    val profile: StoredAspirantProfile,

    val goals: StoredAspirantGoals,

    val onboardingCompleted: Boolean,

    val profileImageBase64: String? = null,

    val subjects: List<UpscSubjectEntity>,

    val lectures: List<UpscLectureEntity>,

    // Calendar history
    val dailyHistory: List<DailyHistoryEntity> = emptyList(),

    // Calendar activity snapshots
    val dailyHistoryActivities: List<DailyHistoryActivityEntity> = emptyList(),

    // Daily timetable settings
    val dailyTimetableSettings: DailyTimetableSettingsEntity? = null,

    // All recurring timetable activities
    val dailyTimetableActivities: List<DailyTimetableEntity> = emptyList(),

    // Daily completion records
    val dailyTimetableCompletions: List<DailyTimetableCompletionEntity> = emptyList(),

    // Actual study sessions
    val dailyStudySessions: List<DailyStudySessionEntity> = emptyList(),

    // Daily sleep records
    val dailySleepRecords: List<DailySleepRecordEntity> = emptyList(),

    // Sunday-only timetable activities
    val sundayTimetableActivities: List<SundayTimetableEntity> = emptyList(),

    val testPerformanceRecords: List<TestPerformanceEntity> = emptyList(),

    // CosmoVault structure and metadata only. Binary file contents are never backed up.
    val vaultResources: List<VaultResourceEntity> = emptyList(),
    @Deprecated("Binary file payloads are not included in current backups.")
    val fileEntries: List<CosmoBackupFileEntry> = emptyList(),

    // Missing in legacy backups means all sections available in that version.
    val includedCategories: List<String> = CosmoBackupCategory.entries.map { it.name }

) {

    companion object {
        const val CURRENT_FORMAT_VERSION = 8
    }
}


/**
 * Binary file payload included in the encrypted backup.
 * ownerType is VAULT or TEST_ATTACHMENT.
 * For TEST_ATTACHMENT, ownerId is the TestPerformanceEntity ID and attachmentIndex
 * preserves the order of the pipe-separated attachment list.
 */
data class CosmoBackupFileEntry(
    val ownerType: String,
    val ownerId: Int,
    val attachmentIndex: Int = -1,
    val relativePath: String = "",
    val fileName: String,
    val mimeType: String = "",
    val contentBase64: String
)
