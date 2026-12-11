package com.cosmotrinity.cosmonavigator.data.upsc.lecture

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface UpscLectureDao {

    @Query("SELECT * FROM upsc_lectures WHERE subjectId = :subjectId ORDER BY lectureNumber ASC")
    fun getLecturesBySubject(subjectId: Int): Flow<List<UpscLectureEntity>>

    @Query("SELECT * FROM upsc_lectures WHERE subjectId = :subjectId ORDER BY lectureNumber ASC")
    suspend fun getLecturesSnapshot(subjectId: Int): List<UpscLectureEntity>

    @Query("SELECT * FROM upsc_lectures WHERE id = :lectureId LIMIT 1")
    fun getLectureById(lectureId: Int): Flow<UpscLectureEntity?>

    @Query("SELECT * FROM upsc_lectures WHERE id = :lectureId LIMIT 1")
    suspend fun getLectureSnapshotById(lectureId: Int): UpscLectureEntity?

    @Query("SELECT COUNT(*) FROM upsc_lectures WHERE subjectId = :subjectId")
    suspend fun getTotalLectureCount(subjectId: Int): Int

    @Query("SELECT COUNT(*) FROM upsc_lectures WHERE subjectId = :subjectId AND isCompleted = 1")
    suspend fun getCompletedLectureCount(subjectId: Int): Int

    @Query("SELECT COUNT(*) FROM upsc_lectures WHERE subjectId = :subjectId AND isCompleted = 0")
    suspend fun getPendingLectureCount(subjectId: Int): Int

    @Query("SELECT COALESCE(MAX(lectureNumber), 0) FROM upsc_lectures WHERE subjectId = :subjectId")
    suspend fun getMaxLectureNumber(subjectId: Int): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLecture(lecture: UpscLectureEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLectures(lectures: List<UpscLectureEntity>): List<Long>

    @Update
    suspend fun updateLecture(lecture: UpscLectureEntity)

    @Query("UPDATE upsc_lectures SET lectureNumber = :newNumber, updatedAt = :updatedAt WHERE id = :lectureId")
    suspend fun updateLectureNumber(lectureId: Int, newNumber: Int, updatedAt: Long)

    @Delete
    suspend fun deleteLecture(lecture: UpscLectureEntity)

    @Query("DELETE FROM upsc_lectures WHERE id = :lectureId")
    suspend fun deleteLectureById(lectureId: Int)

    @Query("DELETE FROM upsc_lectures WHERE subjectId = :subjectId")
    suspend fun deleteLecturesBySubject(subjectId: Int)

    /**
     * Delete and renumber in one Room transaction.
     * Temporary negative numbers avoid collisions with the unique
     * (subjectId, lectureNumber) index while numbers are reassigned.
     */
    @Transaction
    suspend fun deleteAndRenumber(subjectId: Int, lectureId: Int) {
        deleteLectureById(lectureId)
        val remaining = getLecturesSnapshot(subjectId).sortedBy { it.lectureNumber }
        remaining.forEach { lecture ->
            updateLectureNumber(lecture.id, -lecture.lectureNumber, System.currentTimeMillis())
        }
        remaining.forEachIndexed { index, lecture ->
            updateLectureNumber(lecture.id, index + 1, System.currentTimeMillis())
        }
    }

    @Transaction
    suspend fun renumberAll(subjectId: Int) {
        val rows = getLecturesSnapshot(subjectId).sortedBy { it.lectureNumber }
        rows.forEach { updateLectureNumber(it.id, -it.lectureNumber, System.currentTimeMillis()) }
        rows.forEachIndexed { index, row -> updateLectureNumber(row.id, index + 1, System.currentTimeMillis()) }
    }

    @Query("UPDATE upsc_subject_progress SET totalLectures = (SELECT COUNT(*) FROM upsc_lectures WHERE subjectId = :subjectId), completedLectures = (SELECT COUNT(*) FROM upsc_lectures WHERE subjectId = :subjectId AND isCompleted = 1), updatedAt = :updatedAt WHERE id = :subjectId")
    suspend fun syncSubjectLectureStats(subjectId: Int, updatedAt: Long)

    // BACKUP: Export all lectures across every subject.
    @Query("SELECT * FROM upsc_lectures ORDER BY subjectId ASC, lectureNumber ASC")
    suspend fun getAllLecturesForBackup(): List<UpscLectureEntity>

    // RESTORE: Insert lectures with their original database IDs.
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLecturesForRestore(lectures: List<UpscLectureEntity>)

    // RESTORE: Clear lecture records before restoring.
    @Query("DELETE FROM upsc_lectures")
    suspend fun deleteAllLecturesForRestore()
}
