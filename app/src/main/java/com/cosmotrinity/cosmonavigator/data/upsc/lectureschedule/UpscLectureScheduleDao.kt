package com.cosmotrinity.cosmonavigator.data.upsc.lectureschedule

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update

@Dao
interface UpscLectureScheduleDao {
    @Query("SELECT * FROM upsc_lecture_schedules WHERE subjectId = :subjectId LIMIT 1")
    suspend fun getBySubjectId(subjectId: Int): UpscLectureScheduleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(schedule: UpscLectureScheduleEntity)

    @Update
    suspend fun update(schedule: UpscLectureScheduleEntity)

    @Query("""
        UPDATE upsc_lecture_schedules
        SET generatedLectureCount = :generatedCount,
            nextLectureDate = :nextDate,
            nextRunAtMillis = :nextRunAt,
            updatedAt = :updatedAt
        WHERE subjectId = :subjectId
    """)
    suspend fun recordGeneratedOccurrence(
        subjectId: Int,
        generatedCount: Int,
        nextDate: String,
        nextRunAt: Long,
        updatedAt: Long
    )

    @Query("""
        UPDATE upsc_lecture_schedules
        SET isEnabled = 0, updatedAt = :updatedAt
        WHERE subjectId = :subjectId
          AND generatedLectureCount >= targetLectureCount
    """)
    suspend fun markCompletedIfTargetReached(subjectId: Int, updatedAt: Long)

    @Query("DELETE FROM upsc_lecture_schedules WHERE subjectId = :subjectId")
    suspend fun deleteBySubjectId(subjectId: Int)
}
